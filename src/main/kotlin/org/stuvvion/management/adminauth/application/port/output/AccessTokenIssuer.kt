package org.stuvvion.management.adminauth.application.port.output

import java.util.UUID
import org.stuvvion.management.adminauth.domain.model.AdminUser

interface AccessTokenIssuer {
    val ttlSeconds: Long
    fun issue(user: AdminUser, sessionId: UUID): String
}
