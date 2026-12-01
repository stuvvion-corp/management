package org.stuvvion.management.billing.domain.model

import java.util.UUID

sealed interface BillingCaller {
    data object Platform : BillingCaller
    data class Tenant(val organizationId: UUID) : BillingCaller
}