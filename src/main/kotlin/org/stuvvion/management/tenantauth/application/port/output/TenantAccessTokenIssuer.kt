package org.stuvvion.management.tenantauth.application.port.output

import java.util.UUID
import org.stuvvion.management.tenantauth.domain.model.TenantUser

interface TenantAccessTokenIssuer {
    val ttlSeconds: Long
    fun issue(user: TenantUser, sessionId: UUID, scopes: Set<String>): String
}
