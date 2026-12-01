package org.stuvvion.management.plans.api.model

import java.util.UUID

data class PlanVersionSnapshot(
    val planVersionId: UUID,
    val planId: UUID,
    val appKey: String,
    val planKey: String,
    val versionNumber: Int,
    val grants: List<PlanGrantView>,
    val period: String? = null,
)