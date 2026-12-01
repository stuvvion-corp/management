package org.stuvvion.management.adminauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class TwoFactorChallengeRequest(@field:NotBlank @field:Size(max = 200) val challengeToken: String, @field:Size(max = 10) val code: String? = null, @field:Size(max = 20) val recoveryCode: String? = null)
