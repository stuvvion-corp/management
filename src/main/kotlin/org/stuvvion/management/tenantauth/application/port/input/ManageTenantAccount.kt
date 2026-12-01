package org.stuvvion.management.tenantauth.application.port.input

import java.util.UUID
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.result.TenantMember
import org.stuvvion.management.tenantauth.application.result.TenantProfile

interface ManageTenantAccount {
    suspend fun profile(userId: UUID): TenantProfile
    suspend fun changePassword(userId: UUID, sessionId: UUID, current: String, new: String, client: TenantClientInfo)
    suspend fun members(ownerId: UUID): List<TenantMember>
    suspend fun invite(ownerId: UUID, email: String, displayName: String, client: TenantClientInfo)
}
