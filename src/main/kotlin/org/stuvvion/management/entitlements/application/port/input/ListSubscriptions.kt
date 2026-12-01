package org.stuvvion.management.entitlements.application.port.input

import java.util.UUID
import org.stuvvion.management.entitlements.application.query.SubscriptionCursor
import org.stuvvion.management.entitlements.application.result.SubscriptionPage

interface ListSubscriptions {
    suspend fun list(organizationId: UUID, cursor: SubscriptionCursor?, limit: Int): SubscriptionPage
}