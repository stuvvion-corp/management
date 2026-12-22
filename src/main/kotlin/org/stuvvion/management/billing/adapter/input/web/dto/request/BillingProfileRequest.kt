package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

data class BillingProfileRequest(
    @field:Pattern(regexp = "^(RUC|CEDULA|PASSPORT|FOREIGN_ID)$") val idType: String,
    @field:NotBlank @field:Size(max = 20) val idNumber: String,
    @field:NotBlank @field:Size(max = 300) val legalName: String,
    @field:NotBlank @field:Size(max = 300) val address: String,
    @field:NotBlank @field:Size(max = 250) val email: String,
)
