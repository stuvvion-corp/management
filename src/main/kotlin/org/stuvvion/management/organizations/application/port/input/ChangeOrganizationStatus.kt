package org.stuvvion.management.organizations.application.port.input

import java.util.UUID
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.shared.domain.model.Actor

interface ChangeOrganizationStatus {
    suspend fun change(
        id: UUID,
        target: OrganizationStatus,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Organization
}