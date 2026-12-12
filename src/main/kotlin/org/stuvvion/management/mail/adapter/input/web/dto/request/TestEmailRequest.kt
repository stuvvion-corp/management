package org.stuvvion.management.mail.adapter.input.web.dto.request

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class TestEmailRequest(@field:NotBlank @field:Email @field:Size(max = 320) val to: String)
