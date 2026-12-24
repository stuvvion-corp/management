package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

/**
 * [cardToken]: token que devuelve el formulario de Nuvei en el navegador. [accepted], [amountMinor], [period] y [termsVersion]: la aceptación expresa
 * de los cobros recurrentes, tal como se mostró.
 */
data class EnrollAutoRenewalRequest(
    @field:NotBlank @field:Size(max = 128) val cardToken: String,
    @field:Size(max = 20) val cardBrand: String? = null,
    @field:Pattern(regexp = "^[0-9]{4}$") val cardLast4: String? = null,
    @field:Pattern(regexp = "^[0-9]{1,2}/[0-9]{4}$") val cardExpiry: String? = null,
    @field:NotBlank @field:Email @field:Size(max = 254) val payerEmail: String,
    @field:AssertTrue val accepted: Boolean,
    val amountMinor: Long,
    @field:NotBlank @field:Size(max = 20) val period: String,
    @field:NotBlank @field:Size(max = 40) val termsVersion: String,
    @field:Valid val browser: BrowserInfoRequest,
)
