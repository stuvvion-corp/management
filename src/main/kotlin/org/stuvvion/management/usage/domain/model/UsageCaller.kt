package org.stuvvion.management.usage.domain.model

import java.util.UUID

sealed interface UsageCaller {
    data object Platform : UsageCaller
    data class Tenant(
        val organizationId: UUID
    ) : UsageCaller
    data class Service(
        val appKey: String
    ) : UsageCaller
}
