package org.stuvvion.management.entitlements.domain.model

import java.util.UUID

sealed interface Caller {

    data object Platform : Caller

    data class Tenant(val organizationId: UUID) : Caller

    data class Service(val appKey: String) : Caller
}