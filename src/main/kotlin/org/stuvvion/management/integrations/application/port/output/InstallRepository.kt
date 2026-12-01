package org.stuvvion.management.integrations.application.port.output

import java.util.UUID
import org.stuvvion.management.integrations.application.query.ListInstallsQuery
import org.stuvvion.management.integrations.domain.model.IntegrationInstall

interface InstallRepository {
    suspend fun insert(install: IntegrationInstall): IntegrationInstall
    suspend fun findById(id: UUID): IntegrationInstall?
    suspend fun update(install: IntegrationInstall, expectedVersion: Long): IntegrationInstall?
    suspend fun liveIntegrationIds(organizationId: UUID, appKey: String): Set<UUID>
    suspend fun list(query: ListInstallsQuery): List<IntegrationInstall>
}
