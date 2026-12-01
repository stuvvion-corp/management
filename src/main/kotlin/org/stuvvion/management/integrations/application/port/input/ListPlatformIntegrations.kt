package org.stuvvion.management.integrations.application.port.input

import org.stuvvion.management.integrations.domain.model.Integration

interface ListPlatformIntegrations {
    suspend fun list(): List<Integration>
}
