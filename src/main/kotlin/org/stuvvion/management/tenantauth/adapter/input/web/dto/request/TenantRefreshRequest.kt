package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class TenantRefreshRequest(@field:NotBlank @field:Size(max = 200) val refreshToken: String)
