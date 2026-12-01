package org.stuvvion.management.integrations.adapter.input.web.mapper

import org.stuvvion.management.integrations.adapter.input.web.dto.response.CatalogEntryResponse
import org.stuvvion.management.integrations.adapter.input.web.dto.response.InstallResponse
import org.stuvvion.management.integrations.adapter.input.web.dto.response.IntegrationResponse
import org.stuvvion.management.integrations.adapter.input.web.dto.response.TermsResponse
import org.stuvvion.management.integrations.application.result.CatalogEntry
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.integrations.domain.model.IntegrationInstall

fun CommercialTerms.toResponse() = TermsResponse(
    pricingModel.name, currency, activationFeeMinor, recurringFeeMinor, usageUnit, usagePriceMinor, includedUnits, requiresPayment,
)

fun Integration.toResponse() = IntegrationResponse(id, key, name, description, appKeys.sorted(), terms.toResponse(), entitlementKey, status.name, version)

fun CatalogEntry.toResponse() = CatalogEntryResponse(integration.toResponse(), eligible, reason, installed)

fun IntegrationInstall.toResponse() = InstallResponse(
    id, integrationId, organizationId, appKey, status.name, termsSnapshot.toResponse(), configRef, paymentReference, checkoutUrl, requestedBy,
    createdAt, activatedAt, disabledAt, version,
)
