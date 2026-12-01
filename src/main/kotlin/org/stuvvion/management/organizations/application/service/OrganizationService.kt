package org.stuvvion.management.organizations.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.organizations.api.model.OrganizationRef
import org.stuvvion.management.organizations.application.command.CreateOrganizationCommand
import org.stuvvion.management.organizations.application.port.input.ChangeOrganizationStatus
import org.stuvvion.management.organizations.application.port.input.CreateOrganization
import org.stuvvion.management.organizations.application.port.input.GetOrganization
import org.stuvvion.management.organizations.application.port.input.ListOrganizations
import org.stuvvion.management.organizations.application.port.output.OrganizationReader
import org.stuvvion.management.organizations.application.port.output.OrganizationRepository
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.application.query.OrganizationCursor
import org.stuvvion.management.organizations.application.result.OrganizationPage
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.organizations.domain.service.CustomerSlugs
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

class OrganizationService(
    private val repository: OrganizationRepository,
    private val reader: OrganizationReader,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : CreateOrganization, GetOrganization, ListOrganizations, ChangeOrganizationStatus, OrganizationLookup, OrganizationProvisioner {

    override suspend fun exists(id: UUID): Boolean = reader.findById(id) != null

    override suspend fun isActive(id: UUID): Boolean = reader.findById(id)?.status == OrganizationStatus.ACTIVE

    override suspend fun create(command: CreateOrganizationCommand, actor: Actor, correlationId: String?): Organization {
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
        val organization = Organization.create(Uuid7.next(now), Slug.of(command.slug), command.name, now)

        return tx.inTransaction {
            val saved = repository.insert(organization)
            audit.record(
                AuditRecord(
                    actor = actor,
                    action = "organization.create",
                    targetType = "organization",
                    targetId = saved.id.toString(),
                    organizationId = saved.id,
                    outcome = AuditOutcome.SUCCESS,
                    correlationId = correlationId,
                    metadata = mapOf("slug" to saved.slug.value),
                ),
            )
            saved
        }
    }

    override suspend fun createForCustomer(name: String, actorId: String, correlationId: String?): OrganizationRef {
        // Autoservicio: el slug se deriva del nombre + sufijo aleatorio; ante colisión (muy improbable) se reintenta.
        val actor = Actor(actorId, ActorType.PLATFORM_USER)
        var last: ConflictException? = null
        repeat(MAX_SLUG_ATTEMPTS) {
            try {
                val created = create(CreateOrganizationCommand(CustomerSlugs.from(name), name), actor, correlationId)
                return OrganizationRef(created.id, created.slug.value, created.name, created.status == OrganizationStatus.ACTIVE)
            } catch (e: ConflictException) {
                last = e
            }
        }
        throw last ?: ConflictException("could not allocate an organization slug")
    }

    override suspend fun find(id: UUID): OrganizationRef? =
        reader.findById(id)?.let { OrganizationRef(it.id, it.slug.value, it.name, it.status == OrganizationStatus.ACTIVE) }

    override suspend fun get(id: UUID): Organization =
        reader.findById(id) ?: throw NotFoundException("organization")

    override suspend fun list(query: ListOrganizationsQuery): OrganizationPage {
        val limit = query.limit.coerceIn(1, MAX_PAGE)
        val rows = reader.list(query.copy(limit = limit + 1))
        val items = rows.take(limit)
        val next = if (rows.size > limit) items.last().let { OrganizationCursor(it.createdAt, it.id) } else null
        return OrganizationPage(items, next)
    }

    override suspend fun change(
        id: UUID,
        target: OrganizationStatus,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Organization {
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)

        val updated = tx.inTransaction {
            val current = repository.findById(id) ?: throw NotFoundException("organization")
            if (current.version != expectedVersion) throw ConflictException("organization was modified by someone else")
            if (current.status == target) return@inTransaction current

            val result = repository.updateStatus(id, target, expectedVersion, now)
                ?: throw ConflictException("organization was modified by someone else")
            audit.record(
                AuditRecord(
                    actor = actor,
                    action = "organization.status.${target.name.lowercase()}",
                    targetType = "organization",
                    targetId = id.toString(),
                    organizationId = id,
                    outcome = AuditOutcome.SUCCESS,
                    correlationId = correlationId,
                    metadata = mapOf("from" to current.status.name, "to" to target.name),
                ),
            )
            result
        }
        reader.evict(id)
        return updated
    }

    private companion object {
        const val MAX_PAGE = 100
        const val MAX_SLUG_ATTEMPTS = 3
    }
}