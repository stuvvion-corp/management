package org.stuvvion.management.entitlements.application.command

import java.util.UUID

data class AssignSubscriptionCommand(
    val planVersionId: UUID,
    val trialDays: Int
)