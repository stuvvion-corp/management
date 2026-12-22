package org.stuvvion.management.billing.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.port.input.ManageBillingProfile
import org.stuvvion.management.billing.application.port.output.BillingProfileRepository
import org.stuvvion.management.billing.application.port.output.TaxDocumentRepository
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.BillingProfile
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor

class BillingProfileService(
    private val profiles: BillingProfileRepository,
    private val documents: TaxDocumentRepository,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    override val required: Boolean,
) : ManageBillingProfile {

    override suspend fun find(caller: BillingCaller, organizationId: UUID): BillingProfile? {
        authorize(caller, organizationId)
        return profiles.find(organizationId)
    }

    override suspend fun save(caller: BillingCaller, organizationId: UUID, buyer: TaxBuyer, actor: Actor, correlationId: String?): BillingProfile {
        authorize(caller, organizationId)
        return tx.inTransaction {
            val now = clock.instant()
            val profile = BillingProfile(organizationId, buyer, actor.id, now)
            profiles.save(profile)
            // Sin datos personales en la auditoría: solo qué organización y qué tipo de identificación.
            audit.record(AuditRecord(actor, "billing.profile.updated", "organization", organizationId.toString(), organizationId, AuditOutcome.SUCCESS,
                correlationId, mapOf("idType" to buyer.idType.name)))
            for (d in documents.listByOrganization(organizationId, RECENT)) {
                when {
                    d.status == TaxDocumentStatus.PENDING && d.buyer == null -> documents.update(d.copy(nextAttemptAt = now, updatedAt = now))
                    // Nunca llegó a emitirse: los datos nuevos pueden arreglarla.
                    d.status == TaxDocumentStatus.REJECTED && d.externalId == null -> documents.update(d.reopened(now))
                }
            }
            profile
        }
    }

    private fun authorize(caller: BillingCaller, organizationId: UUID) {
        if (caller is BillingCaller.Tenant && caller.organizationId != organizationId) throw NotFoundException("billing profile")
    }

    private companion object { const val RECENT = 100 }
}
