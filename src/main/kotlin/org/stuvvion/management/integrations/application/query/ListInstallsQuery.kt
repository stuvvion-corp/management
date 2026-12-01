package org.stuvvion.management.integrations.application.query

import java.util.UUID
import org.stuvvion.management.integrations.domain.model.InstallStatus

data class ListInstallsQuery(val organizationId: UUID?, val status: InstallStatus?, val cursor: InstallCursor?, val limit: Int)
