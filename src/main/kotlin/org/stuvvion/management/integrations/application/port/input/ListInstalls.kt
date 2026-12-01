package org.stuvvion.management.integrations.application.port.input

import org.stuvvion.management.integrations.application.query.ListInstallsQuery
import org.stuvvion.management.integrations.application.result.InstallPage

interface ListInstalls {
    suspend fun list(query: ListInstallsQuery): InstallPage
}
