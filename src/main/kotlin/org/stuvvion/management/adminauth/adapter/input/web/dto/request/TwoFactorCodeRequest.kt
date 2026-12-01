package org.stuvvion.management.adminauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class TwoFactorCodeRequest(@field:NotBlank @field:Size(max = 10) val code: String)
