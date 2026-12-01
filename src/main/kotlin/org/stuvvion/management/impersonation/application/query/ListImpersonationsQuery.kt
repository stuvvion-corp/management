package org.stuvvion.management.impersonation.application.query

import java.util.UUID

data class ListImpersonationsQuery(val organizationId: UUID?, val cursor: ImpersonationCursor?, val limit: Int)
