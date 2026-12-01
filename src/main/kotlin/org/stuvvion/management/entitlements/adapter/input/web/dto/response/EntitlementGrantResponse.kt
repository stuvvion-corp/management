package org.stuvvion.management.entitlements.adapter.input.web.dto.response

data class EntitlementGrantResponse(
    val key: String,
    val type: String,
    val intValue: Long?,
    val boolValue: Boolean?
)