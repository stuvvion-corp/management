package org.stuvvion.management.incidents.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class CommentIncidentRequest(@field:NotBlank @field:Size(max = 2000) val body: String?)
