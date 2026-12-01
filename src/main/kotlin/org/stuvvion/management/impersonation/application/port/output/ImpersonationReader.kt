package org.stuvvion.management.impersonation.application.port.output

import java.util.UUID
import org.stuvvion.management.impersonation.application.query.ListImpersonationsQuery
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession

interface ImpersonationReader {
    suspend fun findById(id: UUID): ImpersonationSession?
    suspend fun list(query: ListImpersonationsQuery): List<ImpersonationSession>
}
