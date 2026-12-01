package org.stuvvion.management.plans.adapter.input.web.dto.response

data class GrantResponse(
    val key: String,
    val type: String,
    val intValue: Long?,
    val boolValue: Boolean?
)