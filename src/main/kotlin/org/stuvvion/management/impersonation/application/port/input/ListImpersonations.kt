package org.stuvvion.management.impersonation.application.port.input

import org.stuvvion.management.impersonation.application.query.ListImpersonationsQuery
import org.stuvvion.management.impersonation.application.result.ImpersonationPage

interface ListImpersonations {
    suspend fun list(query: ListImpersonationsQuery): ImpersonationPage
}
