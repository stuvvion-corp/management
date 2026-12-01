package org.stuvvion.management.impersonation.application.port.input

import java.util.UUID
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession

interface GetImpersonation {
    suspend fun get(id: UUID): ImpersonationSession
}
