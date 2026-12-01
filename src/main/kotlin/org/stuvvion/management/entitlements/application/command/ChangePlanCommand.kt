package org.stuvvion.management.entitlements.application.command

import java.util.UUID

data class ChangePlanCommand(
    val planVersionId: UUID,
    val timing: ChangeTiming,
    val expectedVersion: Long
)