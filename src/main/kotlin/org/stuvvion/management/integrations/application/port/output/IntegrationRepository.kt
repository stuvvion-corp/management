package org.stuvvion.management.integrations.application.port.output

import org.stuvvion.management.integrations.domain.model.Integration

interface IntegrationRepository {
    suspend fun insert(integration: Integration): Integration
    suspend fun findByKey(key: String): Integration?
    suspend fun listAll(): List<Integration>
    suspend fun listActiveFor(appKey: String): List<Integration>
    suspend fun update(integration: Integration, expectedVersion: Long): Integration?
}
