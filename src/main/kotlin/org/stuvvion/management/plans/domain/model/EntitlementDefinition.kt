package org.stuvvion.management.plans.domain.model

data class EntitlementDefinition(
    val key: EntitlementKey,
    val type: EntitlementType,
    val description: String,
    val unit: String? = null,
    val failurePolicy: FailurePolicy = FailurePolicy.FAIL_CLOSED,
)