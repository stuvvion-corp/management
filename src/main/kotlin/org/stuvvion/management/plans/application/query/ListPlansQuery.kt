package org.stuvvion.management.plans.application.query

data class ListPlansQuery(
    val appKey: String?,
    val cursor: PlanCursor?,
    val limit: Int
)