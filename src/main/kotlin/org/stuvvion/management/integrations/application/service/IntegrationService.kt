package org.stuvvion.management.integrations.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.entitlements.api.EffectiveGrantsApi
import org.stuvvion.management.integrations.application.command.CreateIntegrationCommand
import org.stuvvion.management.integrations.application.port.input.BrowseCatalog
import org.stuvvion.management.integrations.application.port.input.CreateIntegration
import org.stuvvion.management.integrations.application.port.input.ListInstallEvents
import org.stuvvion.management.integrations.application.port.input.ListInstalls
import org.stuvvion.management.integrations.application.port.input.ListPlatformIntegrations
import org.stuvvion.management.integrations.application.port.input.ManageInstall
import org.stuvvion.management.integrations.application.port.input.RequestInstall
import org.stuvvion.management.integrations.application.port.input.RetireIntegration
import org.stuvvion.management.integrations.application.port.output.InstallEventStore
import org.stuvvion.management.integrations.application.port.output.InstallRepository
import org.stuvvion.management.integrations.application.port.output.IntegrationRepository
import org.stuvvion.management.integrations.application.port.output.PaymentAuthorizer
import org.stuvvion.management.integrations.application.query.InstallCursor
import org.stuvvion.management.integrations.application.query.InstallEventCursor
import org.stuvvion.management.integrations.application.query.ListInstallsQuery
import org.stuvvion.management.integrations.application.result.CatalogEntry
import org.stuvvion.management.integrations.application.result.InstallEventPage
import org.stuvvion.management.integrations.application.result.InstallPage
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.InstallEventType
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.IntegrationStatus
import org.stuvvion.management.integrations.domain.model.PaymentDecision
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

class IntegrationService(
    private val integrations: IntegrationRepository,
    private val installs: InstallRepository,
    private val organizations: OrganizationLookup,
    private val grants: EffectiveGrantsApi,
    private val payments: PaymentAuthorizer,
    private val events: InstallEventStore,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : CreateIntegration, ListPlatformIntegrations, RetireIntegration, BrowseCatalog, RequestInstall, ManageInstall, ListInstalls, ListInstallEvents {

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    // ---- catálogo (plataforma) ----
    override suspend fun create(command: CreateIntegrationCommand, actor: Actor, correlationId: String?): Integration {
        val now = now()
        val terms = CommercialTerms(
            command.pricingModel, command.currency, command.activationFeeMinor, command.recurringFeeMinor, command.usageUnit,
            command.usagePriceMinor, command.includedUnits,
        )
        val integration = Integration.create(Uuid7.next(now), command.key, command.name, command.description, command.appKeys, terms, command.entitlementKey, now)
        return tx.inTransaction {
            val saved = integrations.insert(integration)
            record(actor, "integration.create", "integration", saved.key, null, correlationId, mapOf("pricing" to terms.pricingModel.name))
            saved
        }
    }

    override suspend fun list(): List<Integration> = integrations.listAll()

    override suspend fun retire(key: String, expectedVersion: Long, actor: Actor, correlationId: String?): Integration {
        val now = now()
        return tx.inTransaction {
            val current = integrations.findByKey(key) ?: throw NotFoundException("integration")
            if (current.version != expectedVersion) throw ConflictException("integration was modified by someone else")
            val saved = integrations.update(current.copy(status = IntegrationStatus.RETIRED, updatedAt = now), expectedVersion)
                ?: throw ConflictException("integration was modified by someone else")
            record(actor, "integration.retire", "integration", key, null, correlationId, emptyMap())
            saved
        }
    }

    // ---- catálogo (tenant) ----
    override suspend fun browse(organizationId: UUID, appKey: String): List<CatalogEntry> {
        val live = installs.liveIntegrationIds(organizationId, appKey)
        val entitlementGrants = grants.intGrants(organizationId, appKey)
        return integrations.listActiveFor(appKey).map { i ->
            val reason = ineligibility(i, entitlementGrants)
            CatalogEntry(i, reason == null, reason, i.id in live)
        }
    }

    private fun ineligibility(i: Integration, entitlementGrants: Map<String, Long>): String? = when {
        !i.isInstallable() -> "retired"
        i.entitlementKey != null && (entitlementGrants[i.entitlementKey] ?: 0L) < 1L -> "plan_does_not_include_integration"
        else -> null
    }

    // ---- instalación ----
    override suspend fun request(key: String, organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): IntegrationInstall {
        val integration = integrations.findByKey(key)?.takeIf { it.isInstallable() && it.isCompatibleWith(appKey) } ?: throw NotFoundException("integration")
        if (!organizations.isActive(organizationId)) throw ForbiddenOperationException("organization is not active")
        ineligibility(integration, grants.intGrants(organizationId, appKey))?.let { throw ForbiddenOperationException(it) }

        val now = now()
        val base = IntegrationInstall.request(Uuid7.next(now), integration, organizationId, appKey, actor.id, now)
        return tx.inTransaction {
            if (integration.id in installs.liveIntegrationIds(organizationId, appKey)) throw ConflictException("integration already requested or active")
            val inserted = installs.insert(base)
            // La activación técnica ocurre SOLO tras la autorización comercial.
            val final = when {
                !inserted.termsSnapshot.requiresPayment -> inserted.copy(status = InstallStatus.ACTIVE, activatedAt = now, updatedAt = now)
                else -> when (val decision = payments.authorize(inserted)) {
                    is PaymentDecision.Authorized -> inserted.copy(
                        status = InstallStatus.ACTIVE, paymentReference = decision.reference, activatedAt = now, updatedAt = now,
                    )
                    is PaymentDecision.Pending -> inserted.copy(
                        status = InstallStatus.PENDING_PAYMENT, paymentReference = decision.reference, checkoutUrl = decision.checkoutUrl, updatedAt = now,
                    )
                    is PaymentDecision.Declined -> inserted.copy(status = InstallStatus.REJECTED, updatedAt = now)
                }
            }
            val saved = if (final === inserted) inserted else installs.update(final, inserted.version) ?: throw ConflictException("installation was modified by someone else")
            when (saved.status) {
                InstallStatus.ACTIVE -> events.append(Uuid7.next(now), saved.id, InstallEventType.ACTIVATED, now)
                InstallStatus.REJECTED -> events.append(Uuid7.next(now), saved.id, InstallEventType.REJECTED, now)
                else -> Unit
            }
            record(
                actor, "integration.install.request", "integration_install", saved.id.toString(), organizationId, correlationId,
                mapOf("integration" to key, "app_key" to appKey, "status" to saved.status.name, "pricing" to saved.termsSnapshot.pricingModel.name),
            )
            saved
        }
    }

    override suspend fun confirmPayment(id: UUID, reference: String, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall {
        if (reference.isBlank() || reference.length > 200) throw InvalidInputException("invalid payment reference")
        val now = now()
        return mutate(id, null, expectedVersion, actor, "integration.install.confirm_payment", correlationId, InstallEventType.ACTIVATED) { it.confirmPayment(reference.trim(), now) }
    }

    override suspend fun reject(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall {
        val now = now()
        return mutate(id, null, expectedVersion, actor, "integration.install.reject", correlationId, InstallEventType.REJECTED) { it.reject(now) }
    }

    override suspend fun disable(id: UUID, organizationScope: UUID?, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall {
        val now = now()
        return mutate(id, organizationScope, expectedVersion, actor, "integration.install.disable", correlationId, InstallEventType.DISABLED) { it.disable(now) }
    }

    override suspend fun setConfigRef(id: UUID, organizationScope: UUID, configRef: String?, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall {
        val now = now()
        return mutate(id, organizationScope, expectedVersion, actor, "integration.install.configure", correlationId, null) { it.withConfigRef(configRef, now) }
    }

    private suspend fun mutate(
        id: UUID, organizationScope: UUID?, expectedVersion: Long, actor: Actor, action: String, correlationId: String?, event: InstallEventType?,
        change: (IntegrationInstall) -> IntegrationInstall,
    ): IntegrationInstall = tx.inTransaction {
        val current = installs.findById(id) ?: throw NotFoundException("installation")
        if (organizationScope != null && current.organizationId != organizationScope) throw NotFoundException("installation") // no revela ajenas
        if (current.version != expectedVersion) throw ConflictException("installation was modified by someone else")
        val saved = installs.update(change(current), expectedVersion) ?: throw ConflictException("installation was modified by someone else")
        event?.let { events.append(Uuid7.next(saved.updatedAt), saved.id, it, saved.updatedAt) }
        record(actor, action, "integration_install", id.toString(), saved.organizationId, correlationId, mapOf("status" to saved.status.name))
        saved
    }

    override suspend fun list(query: ListInstallsQuery): InstallPage {
        val limit = query.limit.coerceIn(1, MAX_PAGE)
        val rows = installs.list(query.copy(limit = limit + 1))
        val items = rows.take(limit)
        return InstallPage(items, if (rows.size > limit) items.last().let { InstallCursor(it.createdAt, it.id) } else null)
    }

    override suspend fun list(appKey: String, after: InstallEventCursor?, limit: Int): InstallEventPage {
        val size = limit.coerceIn(1, MAX_PAGE)
        val rows = events.listForApp(appKey, after?.createdAt, after?.id, size + 1)
        val items = rows.take(size)
        return InstallEventPage(items, if (rows.size > size) items.last().let { InstallEventCursor(it.createdAt, it.id) } else null)
    }

    private suspend fun record(actor: Actor, action: String, type: String, id: String, org: UUID?, correlationId: String?, meta: Map<String, String>) =
        audit.record(AuditRecord(actor, action, type, id, org, AuditOutcome.SUCCESS, correlationId, meta))

    private companion object { const val MAX_PAGE = 200 }
}
