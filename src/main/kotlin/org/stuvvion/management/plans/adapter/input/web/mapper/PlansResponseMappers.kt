package org.stuvvion.management.plans.adapter.input.web.mapper

import org.stuvvion.management.plans.adapter.input.web.dto.response.EntitlementDefinitionResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.GrantResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanVersionResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanVersionSummaryResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PriceResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PublishedPlanResponse
import org.stuvvion.management.plans.domain.model.EntitlementDefinition
import org.stuvvion.management.plans.domain.model.EntitlementGrant
import org.stuvvion.management.plans.domain.model.GrantValue
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.plans.domain.model.PlanVersionSummary
import org.stuvvion.management.plans.domain.model.Price
import org.stuvvion.management.plans.domain.model.PublishedPlanSummary

internal fun Price.toResponse() = PriceResponse(currency, amountMinor, chargeType.name, period?.name)

internal fun EntitlementGrant.toResponse() = GrantResponse(
    key.value, type.name, (value as? GrantValue.IntValue)?.value, (value as? GrantValue.BoolValue)?.value,
)

internal fun Plan.toResponse() =
    PlanResponse(id, appKey, key.value, name, visibility, organizationId, createdBy, createdAt, updatedAt)

internal fun PlanVersion.toResponse() = PlanVersionResponse(
    id, planId, number, status.name, price.toResponse(), grants.map { it.toResponse() },
    createdBy, createdAt, modifiedBy, updatedAt, approvedBy, approvedAt, publishedAt, retiredAt, version,
)

internal fun PlanVersionSummary.toResponse() =
    PlanVersionSummaryResponse(id, number, status.name, price.toResponse(), publishedAt, retiredAt, version)

internal fun PublishedPlanSummary.toResponse(grants: List<EntitlementGrant>? = null) = PublishedPlanResponse(
    planId = plan.id, appKey = plan.appKey, planKey = plan.key.value, name = plan.name,
    visibility = plan.visibility,
    versionId = versionId, versionNumber = versionNumber, price = price.toResponse(), publishedAt = publishedAt,
    grants = grants?.map { it.toResponse() },
)

internal fun EntitlementDefinition.toResponse() =
    EntitlementDefinitionResponse(key.value, type.name, unit, description, failurePolicy.name)
