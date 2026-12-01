package org.stuvvion.management.usage.application.port.output

import java.util.UUID

interface IncludedQuantities {
    suspend fun includedFor(organizationId: UUID, appKey: String): Map<String, Long>
}