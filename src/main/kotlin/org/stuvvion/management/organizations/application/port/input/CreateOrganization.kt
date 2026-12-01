package org.stuvvion.management.organizations.application.port.input

import org.stuvvion.management.organizations.application.command.CreateOrganizationCommand
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.shared.domain.model.Actor

interface CreateOrganization {
    suspend fun create(command: CreateOrganizationCommand, actor: Actor, correlationId: String?): Organization
}