package org.stuvvion.management.serviceauth.application.service

import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.serviceauth.api.OrganizationTokens
import org.stuvvion.management.serviceauth.application.port.input.IssueOrganizationToken
import org.stuvvion.management.serviceauth.application.result.ServiceToken
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

class OrganizationTokenService(private val tokens: OrganizationTokens, private val organizations: OrganizationLookup, private val audit: AuditRecorder) : IssueOrganizationToken {
    override suspend fun issue(clientId: String, organizationId: UUID, correlationId: String?): ServiceToken? {
        val active = organizations.isActive(organizationId)
        audit.record(
            AuditRecord(Actor(clientId, ActorType.SERVICE), "service-auth.organization-token", "organization", organizationId.toString(), organizationId.takeIf { active },
                if (active) AuditOutcome.SUCCESS else AuditOutcome.DENIED, correlationId),
        )
        return if (active) ServiceToken(tokens.issueFor(organizationId, clientId), tokens.ttlSeconds, emptySet()) else null
    }
}
