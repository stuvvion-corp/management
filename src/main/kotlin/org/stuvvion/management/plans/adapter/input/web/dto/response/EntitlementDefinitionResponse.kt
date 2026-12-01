package org.stuvvion.management.plans.adapter.input.web.dto.response

data class EntitlementDefinitionResponse(
    val key: String,
    val type: String,
    val unit: String?,
    val description: String,
    val failurePolicy: String,
)