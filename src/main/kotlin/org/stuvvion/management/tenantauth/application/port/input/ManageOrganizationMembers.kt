package org.stuvvion.management.tenantauth.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.tenantauth.application.result.TenantMember
import org.stuvvion.management.tenantauth.domain.model.TenantRole

/**
 * Platform side of customer accounts: a STUVVION administrator sees who can sign in to a customer organization and invites its
 * owner (or a member) when the organization was created by hand in Manager, where nobody registered through the portal.
 */
interface ManageOrganizationMembers {
    suspend fun list(organizationId: UUID): List<TenantMember>
    suspend fun invite(organizationId: UUID, email: String, displayName: String, role: TenantRole, actor: Actor, correlationId: String?): TenantMember

    /** Moves the account to another e-mail. The old password and sessions stop working; the new address gets a link to set a password. */
    suspend fun changeEmail(organizationId: UUID, memberId: UUID, email: String, actor: Actor, correlationId: String?): TenantMember
}
