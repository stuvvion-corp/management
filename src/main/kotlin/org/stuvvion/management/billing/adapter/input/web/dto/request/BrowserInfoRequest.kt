package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** Datos del navegador que 3DS exige y el servidor no puede deducir. */
data class BrowserInfoRequest(
    @field:NotBlank @field:Size(max = 35) val language: String,
    val javaEnabled: Boolean,
    @field:Min(1) @field:Max(64) val colorDepth: Int,
    @field:Min(1) @field:Max(20000) val screenHeight: Int,
    @field:Min(1) @field:Max(20000) val screenWidth: Int,
    @field:Min(-1000) @field:Max(1000) val timezoneOffset: Int,
)
