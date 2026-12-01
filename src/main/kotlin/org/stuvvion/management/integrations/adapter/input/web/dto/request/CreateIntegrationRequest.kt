package org.stuvvion.management.integrations.adapter.input.web.dto.request

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.stuvvion.management.integrations.domain.model.PricingModel

data class CreateIntegrationRequest(
    @field:NotBlank @field:Pattern(regexp = "^[a-z][a-z0-9-]{2,59}$") val key: String?,
    @field:NotBlank @field:Size(max = 120) val name: String?,
    @field:Size(max = 1000) val description: String?,
    @field:NotEmpty @field:Size(max = 20) val appKeys: Set<String>?,
    @field:NotNull val pricingModel: PricingModel?,
    @field:NotBlank @field:Pattern(regexp = "^[A-Z]{3}$") val currency: String?,
    @field:Min(0) val activationFeeMinor: Long?,
    @field:Min(0) val recurringFeeMinor: Long?,
    @field:Size(max = 40) val usageUnit: String?,
    @field:Min(0) val usagePriceMinor: Long?,
    @field:Min(0) val includedUnits: Long?,
    @field:Size(max = 100) val entitlementKey: String?,
)
